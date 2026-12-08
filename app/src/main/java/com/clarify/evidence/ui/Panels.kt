package com.clarify.evidence.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.clarify.evidence.data.EvidenceItem
import com.clarify.evidence.data.EvidenceStore
import com.clarify.evidence.media.FilterCategory
import com.clarify.evidence.media.FilterInstance
import com.clarify.evidence.media.FilterParam
import com.clarify.evidence.media.FilterType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong

private fun FilterCategory.tint(): Color = when (this) {
    FilterCategory.ADJUST -> Workbench.Accent
    FilterCategory.CORRECT -> Workbench.Warning
    FilterCategory.FILTER -> Color(0xFFA88BFF)
}

// ---------------------------------------------------------------- filter library

/**
 * The filter library. Every entry is a process that can be appended to the chain; tapping one adds
 * it and the settings panel opens on it, exactly like picking a filter in a desktop suite.
 */
@Composable
fun FilterLibraryPanel(
    chain: List<FilterInstance>,
    onAdd: (FilterType) -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    val matches = FilterType.values().filter { type ->
        query.isBlank() ||
            type.label.contains(query, ignoreCase = true) ||
            type.blurb.contains(query, ignoreCase = true) ||
            type.category.label.contains(query, ignoreCase = true)
    }

    Column(modifier = modifier.fillMaxSize().background(Workbench.Panel)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .background(Workbench.PanelRaised)
                .padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            WbIcon(WbGlyph.SEARCH, size = 13.dp, tint = Workbench.Faint)
            Spacer(Modifier.width(7.dp))
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = TextStyle(color = Workbench.Text, fontSize = 11.sp),
                cursorBrush = SolidColor(Workbench.Accent),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    Box {
                        if (query.isEmpty()) {
                            Text(
                                "Search filters by name or purpose…",
                                fontSize = 11.sp,
                                color = Workbench.Faint
                            )
                        }
                        inner()
                    }
                }
            )
            if (query.isNotEmpty()) {
                WbIcon(
                    WbGlyph.CLOSE,
                    size = 13.dp,
                    tint = Workbench.Muted,
                    modifier = Modifier
                        .clip(RoundedCornerShape(2.dp))
                        .clickable { query = "" }
                        .padding(3.dp)
                )
            }
        }
        Hairline()

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 10.dp)
        ) {
            FilterCategory.values().forEach { category ->
                val entries = matches.filter { it.category == category }
                if (entries.isEmpty()) return@forEach
                item(key = "header-${category.name}") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            Modifier
                                .width(3.dp)
                                .height(12.dp)
                                .background(category.tint())
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            category.label.uppercase(),
                            fontSize = 9.sp,
                            letterSpacing = 0.9.sp,
                            fontWeight = FontWeight.Medium,
                            color = category.tint(),
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "${entries.size}",
                            fontSize = 9.sp,
                            fontFamily = Workbench.Monospace,
                            color = Workbench.Faint
                        )
                    }
                }
                items(entries, key = { it.name }) { type ->
                    FilterRow(
                        type = type,
                        inChain = chain.count { it.type == type },
                        onAdd = { onAdd(type) }
                    )
                    Hairline(Workbench.Border.copy(alpha = 0.5f))
                }
            }

            if (matches.isEmpty()) {
                item {
                    EmptyHint(
                        title = "No filters match",
                        body = "Clear the search to see the Adjust, Correct and Filter groups."
                    )
                }
            }

            item {
                Text(
                    "Tap a filter to append it to Chain 1. Filters stay editable, disableable and " +
                        "re-orderable for the whole session.",
                    fontSize = 9.sp,
                    lineHeight = 13.sp,
                    color = Workbench.Faint,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun FilterRow(type: FilterType, inChain: Int, onAdd: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onAdd)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    type.label,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = Workbench.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (inChain > 0) {
                    Spacer(Modifier.width(6.dp))
                    WbTag("×$inChain", Workbench.Accent)
                }
            }
            Spacer(Modifier.height(1.dp))
            Text(
                type.blurb,
                fontSize = 8.5.sp,
                lineHeight = 11.sp,
                color = Workbench.Faint,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Text("+", fontSize = 16.sp, color = Workbench.Accent)
    }
}

// ---------------------------------------------------------------- filter settings

@Composable
fun FilterSettingsPanel(
    filter: FilterInstance?,
    position: Int,
    chainSize: Int,
    onChange: (FilterInstance) -> Unit,
    onSetting: (FilterInstance) -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onDelete: () -> Unit,
    onMove: (Int) -> Unit,
    onDuplicate: () -> Unit,
    onOpenLibrary: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize().background(Workbench.Panel)) {
        PanelHeader("Filter Settings") {
            if (filter != null) {
                Text(
                    "STEP ${position + 1} / $chainSize",
                    fontSize = 8.5.sp,
                    fontFamily = Workbench.Monospace,
                    color = Workbench.Faint
                )
            }
        }
        if (filter == null) {
            EmptyHint(
                title = "No filter selected",
                body = "Select a step on the chain to edit its parameters, or add a filter from the library.",
                modifier = Modifier.weight(1f)
            )
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                SmallAction("OPEN FILTER LIBRARY", onOpenLibrary, tone = Workbench.Accent)
            }
        } else Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(filter.type.label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        WbTag(filter.type.category.label, filter.type.category.tint())
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (filter.enabled) "IN RENDER" else "BYPASSED",
                            fontSize = 8.sp,
                            fontFamily = Workbench.Monospace,
                            color = if (filter.enabled) Workbench.Good else Workbench.Faint
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SmallAction("RESET", onClick = { onSetting(filter.copy(params = filter.type.defaults())) })
                    SmallAction("DELETE", onClick = onDelete, tone = Workbench.Danger)
                }
            }

            Spacer(Modifier.height(7.dp))
            Text(
                filter.type.blurb,
                fontSize = 9.5.sp,
                lineHeight = 14.sp,
                color = Workbench.Muted
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 9.dp)
                    .background(Workbench.PanelRaised)
                    .padding(horizontal = 8.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TinyCheck(checked = filter.enabled, onChange = onToggleEnabled)
                Spacer(Modifier.width(8.dp))
                Text("ENABLED IN CHAIN", fontSize = 9.sp, letterSpacing = 0.5.sp, color = Workbench.Muted)
            }

            SectionLabel("Parameters", trailing = if (filter.type.params.isEmpty()) "NONE" else "${filter.type.params.size}")
            if (filter.type.params.isEmpty()) {
                Text(
                    "This filter has no parameters. It is applied exactly as named.",
                    fontSize = 9.5.sp,
                    color = Workbench.Faint,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
            } else {
                filter.type.params.forEach { param ->
                    val value = filter.value(param)
                    if (param.isChoice) {
                        ChoiceGrid(
                            param = param,
                            value = value.roundToInt(),
                            enabled = true,
                            onSelect = { index ->
                                onSetting(
                                    filter.copy(params = filter.params + (param.key to index.toFloat()))
                                )
                            }
                        )
                    } else {
                        DenseSlider(
                            param = param,
                            value = value,
                            enabled = true,
                            onChange = { newValue ->
                                onChange(
                                    filter.copy(params = filter.params + (param.key to param.clamp(newValue)))
                                )
                            }
                        )
                    }
                }
            }

            SectionLabel("Chain order")
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                SmallAction("MOVE UP", onClick = { onMove(-1) }, enabled = position > 0)
                SmallAction("MOVE DOWN", onClick = { onMove(1) }, enabled = position < chainSize - 1)
                Spacer(Modifier.weight(1f))
                SmallAction("DUPLICATE", onClick = onDuplicate, tone = Workbench.Accent)
            }

            Text(
                "Changes are applied to the preview as you make them. Only enabled filters are " +
                    "rendered and logged at export.",
                fontSize = 8.5.sp,
                lineHeight = 12.sp,
                color = Workbench.Faint,
                modifier = Modifier.padding(top = 8.dp, bottom = 16.dp)
            )
        }
    }
}

// ---------------------------------------------------------------- chain strip

/** The History strip under the viewer: one card per chain step, with a live enable checkbox. */
@Composable
fun ChainStrip(
    chain: List<FilterInstance>,
    selectedId: String?,
    isVideo: Boolean,
    sourceName: String,
    onSelect: (String) -> Unit,
    onToggle: (String, Boolean) -> Unit,
    onAdd: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.background(Workbench.Panel)) {
        PanelHeader("History · Chain 1") {
            Text(
                "${chain.count { it.enabled }} ACTIVE / ${chain.size}",
                fontSize = 8.5.sp,
                fontFamily = Workbench.Monospace,
                color = Workbench.Faint
            )
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 7.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            item(key = "source") {
                Column(
                    modifier = Modifier
                        .width(104.dp)
                        .height(56.dp)
                        .background(Workbench.Viewer)
                        .border(1.dp, Workbench.Border, RoundedCornerShape(2.dp))
                        .padding(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(4.dp).clip(RoundedCornerShape(4.dp)).background(Workbench.Good))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            if (isVideo) "VIDEO LOADER" else "IMAGE LOADER",
                            fontSize = 7.5.sp,
                            letterSpacing = 0.5.sp,
                            color = Workbench.Good
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        sourceName,
                        fontSize = 8.5.sp,
                        fontFamily = Workbench.Monospace,
                        color = Workbench.Muted,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            itemsIndexed(chain, key = { _, filter -> filter.id }) { index, filter ->
                val selected = filter.id == selectedId
                Column(
                    modifier = Modifier
                        .width(136.dp)
                        .height(60.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (selected) Workbench.AccentDeep else Workbench.Row)
                        .border(
                            1.dp,
                            if (selected) Workbench.Accent else Workbench.Border,
                            RoundedCornerShape(2.dp)
                        )
                        .clickable { onSelect(filter.id) }
                        .padding(horizontal = 6.dp, vertical = 5.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "%02d".format(index + 1),
                            fontSize = 8.sp,
                            fontFamily = Workbench.Monospace,
                            color = if (filter.enabled) Workbench.Accent else Workbench.Faint
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            filter.type.label,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (filter.enabled) Workbench.Text else Workbench.Faint,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(3.dp))
                        TinyCheck(
                            checked = filter.enabled,
                            onChange = { onToggle(filter.id, it) }
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        filter.changedSummary(),
                        fontSize = 8.sp,
                        lineHeight = 10.sp,
                        color = if (filter.enabled) Workbench.Muted else Workbench.Faint,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            item(key = "add") {
                Column(
                    modifier = Modifier
                        .width(88.dp)
                        .height(56.dp)
                        .border(1.dp, Workbench.BorderStrong, RoundedCornerShape(2.dp))
                        .clickable(onClick = onAdd)
                        .padding(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("+", fontSize = 15.sp, color = Workbench.Accent)
                    Text(
                        "ADD FILTER",
                        fontSize = 7.5.sp,
                        letterSpacing = 0.4.sp,
                        color = Workbench.Muted
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------- history panel

@Composable
fun HistoryPanel(
    chain: List<FilterInstance>,
    selectedId: String?,
    canUndo: Boolean,
    undoLabel: String?,
    onSelect: (String) -> Unit,
    onToggle: (String, Boolean) -> Unit,
    onMove: (String, Int) -> Unit,
    onDuplicate: (String) -> Unit,
    onDelete: (String) -> Unit,
    onClear: () -> Unit,
    onUndo: () -> Unit,
    onOpenLibrary: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize().background(Workbench.Panel)) {
        PanelHeader("History · Chain 1") {
            SmallAction(
                if (undoLabel.isNullOrBlank()) "UNDO" else "UNDO ${undoLabel.uppercase()}",
                onUndo,
                enabled = canUndo
            )
            SmallAction("CLEAR", onClear, enabled = chain.isNotEmpty(), tone = Workbench.Danger)
        }
        if (chain.isEmpty()) {
            EmptyHint(
                title = "Chain is empty",
                body = "The loader is the first step. Add a filter to start building a non-destructive chain.",
                modifier = Modifier.weight(1f)
            )
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.Center
            ) {
                SmallAction("ADD FIRST FILTER", onOpenLibrary, tone = Workbench.Accent)
            }
        } else {
            LazyColumn(modifier = Modifier.weight(1f)) {
                itemsIndexed(chain, key = { _, filter -> filter.id }) { index, filter ->
                    val selected = filter.id == selectedId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (selected) Workbench.RowSelected else Color.Transparent)
                            .clickable { onSelect(filter.id) }
                            .padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "%02d".format(index + 1),
                            fontSize = 9.sp,
                            fontFamily = Workbench.Monospace,
                            color = if (filter.enabled) Workbench.Accent else Workbench.Faint,
                            modifier = Modifier.width(22.dp)
                        )
                        TinyCheck(
                            checked = filter.enabled,
                            onChange = { onToggle(filter.id, it) }
                        )
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                filter.type.label,
                                fontSize = 10.5.sp,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (filter.enabled) Workbench.Text else Workbench.Faint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                filter.changedSummary(),
                                fontSize = 8.sp,
                                color = Workbench.Faint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        HistoryIconButton(
                            glyph = WbGlyph.UP,
                            description = "Move ${filter.type.label} up",
                            enabled = index > 0
                        ) { onMove(filter.id, -1) }
                        HistoryIconButton(
                            glyph = WbGlyph.DOWN,
                            description = "Move ${filter.type.label} down",
                            enabled = index < chain.size - 1
                        ) { onMove(filter.id, 1) }
                        HistoryIconButton(
                            glyph = WbGlyph.COPY,
                            description = "Duplicate ${filter.type.label}"
                        ) { onDuplicate(filter.id) }
                        HistoryIconButton(
                            glyph = WbGlyph.TRASH,
                            description = "Delete ${filter.type.label}",
                            tint = Workbench.Danger
                        ) { onDelete(filter.id) }
                    }
                    Hairline(Workbench.Border.copy(alpha = 0.5f))
                }
                item {
                    Text(
                        "Only enabled filters are rendered. The chain is saved with the exhibit; " +
                            "moving a filter changes the result, so keep the restoration order in mind.",
                        fontSize = 8.5.sp,
                        lineHeight = 12.sp,
                        color = Workbench.Faint,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun HistoryIconButton(
    glyph: WbGlyph,
    description: String,
    enabled: Boolean = true,
    tint: Color = Workbench.Muted,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(26.dp)
            .clip(RoundedCornerShape(2.dp))
            .semantics { contentDescription = description }
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        WbIcon(glyph, size = 15.dp, tint = if (enabled) tint else Workbench.Faint.copy(alpha = 0.4f))
    }
}

// ---------------------------------------------------------------- video timeline

@Composable
fun VideoTimeline(
    durationMs: Long,
    frameMs: Long,
    frameRate: Double?,
    onSeek: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    val stepMs = frameRate
        ?.takeIf { it.isFinite() && it > 0.0 }
        ?.let { (1000.0 / it).roundToLong().coerceAtLeast(1L) }
        ?: 40L
    val stepLabel = if (frameRate != null) {
        String.format(Locale.US, "%.2f FPS · STEP %d MS", frameRate, stepMs)
    } else {
        "FPS UNKNOWN · STEP $stepMs MS"
    }
    var dragMs by remember { mutableStateOf<Long?>(null) }
    val displayed = (dragMs ?: frameMs).coerceIn(0L, safeDuration)
    val latestSeek by rememberUpdatedState(onSeek)
    val latestDuration by rememberUpdatedState(safeDuration)

    Column(modifier = modifier.background(Workbench.Panel)) {
        PanelHeader("Timeline") {
            Text(stepLabel, fontSize = 8.sp, fontFamily = Workbench.Monospace, color = Workbench.Faint)
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SmallAction(
                if (frameRate != null) "−1 FRAME" else "−$stepMs MS",
                onClick = { latestSeek((frameMs - stepMs).coerceIn(0L, safeDuration)) }
            )
            SmallAction(
                if (frameRate != null) "+1 FRAME" else "+$stepMs MS",
                onClick = { latestSeek((frameMs + stepMs).coerceIn(0L, safeDuration)) }
            )
            Spacer(Modifier.weight(1f))
            Text(
                "${timecode(displayed)} / ${timecode(durationMs)}",
                fontSize = 9.sp,
                fontFamily = Workbench.Monospace,
                color = Workbench.Muted
            )
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .pointerInput(safeDuration) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        fun emit(x: Float) {
                            val width = size.width.toFloat().coerceAtLeast(1f)
                            dragMs = ((x / width).coerceIn(0f, 1f) * latestDuration).toLong()
                        }
                        emit(down.position.x)
                        down.consume()
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull() ?: break
                            if (!change.pressed) {
                                dragMs?.let(latestSeek)
                                dragMs = null
                                break
                            }
                            emit(change.position.x)
                            change.consume()
                        }
                    }
                }
        ) {
            val centerY = size.height / 2f
            val fraction = (displayed.toFloat() / safeDuration).coerceIn(0f, 1f)
            drawLine(Workbench.BorderStrong, Offset(0f, centerY), Offset(size.width, centerY), 3.dp.toPx())
            // Ticks every 1/20 of the timeline make scrubbing readable like a video timeline.
            for (tick in 0..20) {
                val x = size.width * tick / 20f
                val height = if (tick % 5 == 0) size.height * 0.7f else size.height * 0.35f
                drawLine(
                    Workbench.BorderStrong,
                    Offset(x, centerY - height / 2f),
                    Offset(x, centerY + height / 2f),
                    1.dp.toPx()
                )
            }
            drawLine(
                Workbench.Accent,
                Offset(0f, centerY),
                Offset(size.width * fraction, centerY),
                3.dp.toPx()
            )
            drawCircle(Workbench.Accent, radius = 5.dp.toPx(), center = Offset(size.width * fraction, centerY))
            drawCircle(Workbench.Viewer, radius = 2.dp.toPx(), center = Offset(size.width * fraction, centerY))
        }
    }
}

// ---------------------------------------------------------------- info panel

@Composable
fun InfoPanel(
    item: EvidenceItem,
    chain: List<FilterInstance>,
    annotationCount: Int,
    integrity: Boolean?,
    preview: Bitmap?,
    outputs: List<File>,
    reports: List<File>,
    onVerify: () -> Unit,
    onReport: () -> Unit,
    onShareOutput: (File) -> Unit,
    onShareReport: (File) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Workbench.Panel)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp)
    ) {
        SectionLabel("Integrity", trailing = if (integrity == null) "NOT CHECKED" else "CHECKED")
        Row(verticalAlignment = Alignment.CenterVertically) {
            WbTag(
                when (integrity) {
                    true -> "VERIFIED"
                    false -> "HASH MISMATCH"
                    null -> "UNVERIFIED"
                },
                when (integrity) {
                    true -> Workbench.Good
                    false -> Workbench.Danger
                    null -> Workbench.Muted
                }
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "SHA-256 recorded at import",
                fontSize = 9.sp,
                color = Workbench.Faint,
                modifier = Modifier.weight(1f)
            )
            SmallAction("VERIFY", onVerify, tone = Workbench.Accent)
        }
        Spacer(Modifier.height(5.dp))
        Text(
            item.sha256.chunked(32).joinToString("\n"),
            fontSize = 8.5.sp,
            lineHeight = 12.sp,
            fontFamily = Workbench.Monospace,
            color = Workbench.Muted,
            modifier = Modifier
                .fillMaxWidth()
                .background(Workbench.Viewer)
                .border(1.dp, Workbench.Border, RoundedCornerShape(2.dp))
                .padding(7.dp)
        )
        if (integrity == false) {
            Text(
                "The stored original no longer matches the hash recorded at import. Stop and report this before relying on any output.",
                fontSize = 9.sp,
                lineHeight = 13.sp,
                color = Workbench.Danger,
                modifier = Modifier.padding(top = 5.dp)
            )
        }

        SectionLabel("Luminance histogram", trailing = "CHAIN OUTPUT · PREVIEW")
        HistogramView(preview)

        SectionLabel("Exhibit details", trailing = "${item.details.size} FIELDS")
        item.details.forEach { (key, value) ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                Text(
                    key,
                    fontSize = 9.sp,
                    color = Workbench.Faint,
                    modifier = Modifier.width(112.dp)
                )
                Text(
                    value,
                    fontSize = 9.sp,
                    fontFamily = Workbench.Monospace,
                    color = Workbench.Muted,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        SectionLabel("Filter chain", trailing = "${chain.size} STEPS")
        Row(
            modifier = Modifier.fillMaxWidth().background(Workbench.Viewer).padding(7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                if (chain.isEmpty()) {
                    Text("No filters. Exporting writes the stored pixels unchanged.", fontSize = 9.sp, color = Workbench.Faint)
                } else {
                    chain.forEachIndexed { index, filter ->
                        Text(
                            "${index + 1}. ${filter.describe()}",
                            fontSize = 8.5.sp,
                            lineHeight = 12.sp,
                            color = if (filter.enabled) Workbench.Muted else Workbench.Faint
                        )
                    }
                }
            }
        }

        SectionLabel("Overlay annotations", trailing = "$annotationCount MARKS")
        Text(
            if (annotationCount == 0) {
                "No annotations. The Examine tab can add arrows, boxes, labels and pixel measurements."
            } else {
                "$annotationCount overlay annotation${if (annotationCount == 1) "" else "s"} " +
                    "stored with this exhibit. They are drawn on the report's comparison image and " +
                    "listed in its annotations section."
            },
            fontSize = 9.sp,
            lineHeight = 13.sp,
            color = Workbench.Faint,
            modifier = Modifier.padding(vertical = 3.dp)
        )

        SectionLabel("Exported stills", trailing = "${outputs.size} FILES")
        FileShareList(
            files = outputs,
            emptyText = "No rendered PNGs yet. Export writes one into the exhibit's storage and logs its hash.",
            onShare = onShareOutput
        )

        SectionLabel("Generated reports", trailing = "${reports.size} FILES")
        FileShareList(
            files = reports,
            emptyText = "No PDF reports yet. Generating one writes it into report storage and logs it.",
            onShare = onShareReport
        )

        SectionLabel("Processing log", trailing = "${item.operations.size} ENTRIES")
        item.operations.reversed().forEach { operation ->
            Column(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                Text(
                    "${EvidenceStore.formatTimestamp(operation.at)}  ·  ${operation.tool}",
                    fontSize = 8.5.sp,
                    fontFamily = Workbench.Monospace,
                    color = Workbench.Accent
                )
                Text(
                    operation.detail,
                    fontSize = 9.sp,
                    lineHeight = 12.sp,
                    color = Workbench.Muted
                )
                operation.output?.let {
                    Text(
                        it,
                        fontSize = 8.5.sp,
                        lineHeight = 11.sp,
                        fontFamily = Workbench.Monospace,
                        color = Workbench.Faint
                    )
                }
            }
            Hairline(Workbench.Border.copy(alpha = 0.4f))
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            SmallAction("VERIFY ORIGINAL", onVerify, tone = Workbench.Accent)
            SmallAction("GENERATE PDF REPORT", onReport, tone = Workbench.Accent)
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun FileShareList(
    files: List<File>,
    emptyText: String,
    onShare: (File) -> Unit
) {
    if (files.isEmpty()) {
        Text(
            emptyText,
            fontSize = 9.sp,
            lineHeight = 13.sp,
            color = Workbench.Faint,
            modifier = Modifier.padding(vertical = 3.dp)
        )
    } else {
        files.forEach { file ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        file.name,
                        fontSize = 8.5.sp,
                        fontFamily = Workbench.Monospace,
                        color = Workbench.Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        "${formatBytes(file.length())} · ${EvidenceStore.formatTimestamp(file.lastModified())}",
                        fontSize = 8.sp,
                        color = Workbench.Faint
                    )
                }
                SmallAction("SHARE", { onShare(file) }, tone = Workbench.Accent)
            }
            Hairline(Workbench.Border.copy(alpha = 0.4f))
        }
    }
}

@Composable
private fun HistogramView(bitmap: Bitmap?) {
    val bins by produceState<IntArray?>(null, bitmap) {
        value = withContext(Dispatchers.Default) {
            val source = bitmap ?: return@withContext null
            if (source.width <= 0 || source.height <= 0) return@withContext null
            val pixels = IntArray(source.width * source.height)
            source.getPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
            val histogram = IntArray(64)
            for (pixel in pixels) {
                val r = (pixel shr 16) and 0xFF
                val g = (pixel shr 8) and 0xFF
                val b = pixel and 0xFF
                val luma = (r * 77 + g * 150 + b * 29) shr 8
                histogram[(luma / 4).coerceIn(0, 63)]++
            }
            histogram
        }
    }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(58.dp)
            .background(Workbench.Viewer)
            .border(1.dp, Workbench.Border, RoundedCornerShape(2.dp))
    ) {
        val data = bins
        if (data == null) {
            Text(
                "Building histogram…",
                fontSize = 9.sp,
                color = Workbench.Faint,
                modifier = Modifier.align(Alignment.Center)
            )
        } else {
            Canvas(Modifier.fillMaxSize().padding(5.dp)) {
                for (line in 1..3) {
                    val y = size.height * line / 4f
                    drawLine(Workbench.Border, Offset(0f, y), Offset(size.width, y), 1f)
                }
                val peak = max(1, data.maxOrNull() ?: 1)
                val barWidth = size.width / data.size
                data.forEachIndexed { index, count ->
                    val height = size.height * count / peak
                    drawRect(
                        color = Workbench.Accent.copy(alpha = 0.7f),
                        topLeft = Offset(index * barWidth, size.height - height),
                        size = Size(max(0.6f, barWidth - 0.7f), height)
                    )
                }
            }
            Row(
                Modifier.fillMaxWidth().align(Alignment.BottomCenter).padding(horizontal = 6.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("0", fontSize = 7.sp, fontFamily = Workbench.Monospace, color = Workbench.Faint)
                Text("128", fontSize = 7.sp, fontFamily = Workbench.Monospace, color = Workbench.Faint)
                Text("255", fontSize = 7.sp, fontFamily = Workbench.Monospace, color = Workbench.Faint)
            }
        }
    }
}
