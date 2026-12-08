package com.clarify.evidence.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.clarify.evidence.media.Annotation
import java.util.Locale
import kotlin.math.roundToInt

enum class CompareMode(val label: String, val hint: String) {
    SINGLE(
        "Single",
        "Shows the chain output, or the source while Show Input is on."
    ),
    SIDE(
        "Side by side",
        "Source on the left, chain output on the right. Zoom and pan move both."
    ),
    BLINK(
        "Blink",
        "Alternates the source and chain output at the chosen interval."
    ),
    DIFFERENCE(
        "Difference",
        "Absolute per-channel difference: black is unchanged, brighter is a larger change."
    ),
    WIPE(
        "Wipe",
        "The slider reveals the source across the chain output."
    ),
    OVERLAY(
        "Overlay",
        "Blends the source over the chain output. Lower opacity shows more output."
    )
}

enum class AnnotationTool(val label: String) {
    OFF("Off"),
    ARROW("Arrow"),
    BOX("Box"),
    TEXT("Text"),
    MEASURE("Measure")
}

/**
 * Controls for source/output comparison and non-destructive annotations. These are deliberately
 * separate from the filter chain: comparison is a view mode, annotations are overlays, and neither
 * changes the stored evidence pixels.
 */
@Composable
fun ExaminePanel(
    compareMode: CompareMode,
    onCompareMode: (CompareMode) -> Unit,
    blinkMs: Float,
    onBlinkMs: (Float) -> Unit,
    wipe: Float,
    onWipe: (Float) -> Unit,
    overlay: Float,
    onOverlay: (Float) -> Unit,
    diffGain: Float,
    onDiffGain: (Float) -> Unit,
    differenceNote: String?,
    annotations: List<Annotation>,
    annotationTool: AnnotationTool,
    onAnnotationTool: (AnnotationTool) -> Unit,
    imageWidth: Int,
    imageHeight: Int,
    onDeleteAnnotation: (String) -> Unit,
    onClearAnnotations: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize().background(Workbench.Panel)) {
        PanelHeader("Examine") {
            Text(
                "SOURCE ↔ OUTPUT",
                fontSize = 8.sp,
                letterSpacing = 0.6.sp,
                color = Workbench.Faint
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp)
        ) {
            SectionLabel("Compare", trailing = compareMode.label.uppercase())
            Text(
                "Compare the source against the enabled chain. Nothing here changes the chain, " +
                    "the annotations or the stored original.",
                fontSize = 9.sp,
                lineHeight = 13.sp,
                color = Workbench.Faint
            )
            Spacer(Modifier.height(7.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                CompareChip(CompareMode.SINGLE, compareMode, onCompareMode, Modifier.weight(1f))
                CompareChip(CompareMode.SIDE, compareMode, onCompareMode, Modifier.weight(1f))
                CompareChip(CompareMode.BLINK, compareMode, onCompareMode, Modifier.weight(1f))
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                CompareChip(CompareMode.DIFFERENCE, compareMode, onCompareMode, Modifier.weight(1f))
                CompareChip(CompareMode.WIPE, compareMode, onCompareMode, Modifier.weight(1f))
                CompareChip(CompareMode.OVERLAY, compareMode, onCompareMode, Modifier.weight(1f))
            }
            Text(
                compareMode.hint,
                fontSize = 9.sp,
                lineHeight = 13.sp,
                color = Workbench.Muted,
                modifier = Modifier.padding(top = 8.dp)
            )

            when (compareMode) {
                CompareMode.BLINK -> DenseValueSlider(
                    label = "Blink interval",
                    value = blinkMs,
                    min = 200f,
                    max = 2000f,
                    enabled = true,
                    display = { String.format(Locale.US, "%.1f s", it / 1000f) },
                    onChange = onBlinkMs
                )

                CompareMode.WIPE -> DenseValueSlider(
                    label = "Wipe position",
                    value = wipe,
                    min = 0f,
                    max = 1f,
                    enabled = true,
                    display = { "${(it * 100f).roundToInt()}%" },
                    onChange = onWipe
                )

                CompareMode.OVERLAY -> DenseValueSlider(
                    label = "Input opacity",
                    value = overlay,
                    min = 0f,
                    max = 1f,
                    enabled = true,
                    display = { "${(it * 100f).roundToInt()}%" },
                    onChange = onOverlay
                )

                CompareMode.DIFFERENCE -> DenseValueSlider(
                    label = "Difference gain",
                    value = diffGain,
                    min = 1f,
                    max = 16f,
                    enabled = true,
                    display = { String.format(Locale.US, "×%.1f", it) },
                    onChange = onDiffGain
                )

                CompareMode.SINGLE, CompareMode.SIDE -> Unit
            }

            differenceNote?.let {
                Text(
                    it,
                    fontSize = 9.sp,
                    lineHeight = 13.sp,
                    color = Workbench.Warning,
                    modifier = Modifier.padding(top = 6.dp)
                )
            }

            SectionLabel("Annotations", trailing = "${annotations.size} marks")
            Text(
                "Annotations are overlays stored with the exhibit. They do not enter the filter " +
                    "chain and never modify the original. Video marks are tied to the frame where " +
                    "they were placed. Measurements are preview pixels, not calibrated real-world units.",
                fontSize = 9.sp,
                lineHeight = 13.sp,
                color = Workbench.Faint
            )
            Spacer(Modifier.height(7.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AnnotationTool.values().forEach { tool ->
                    ToolChip(tool, annotationTool, onAnnotationTool)
                }
            }
            Text(
                when (annotationTool) {
                    AnnotationTool.OFF ->
                        "Pick a tool, then drag on the image. Text places a label at a tapped point."
                    AnnotationTool.TEXT ->
                        "Annotation mode: tap the image to place a text label."
                    AnnotationTool.MEASURE ->
                        "Annotation mode: drag across the feature to measure it in preview pixels."
                    else ->
                        "Annotation mode: drag on the image. Use the viewer buttons for zoom."
                },
                fontSize = 9.sp,
                lineHeight = 13.sp,
                color = if (annotationTool == AnnotationTool.OFF) Workbench.Faint else Workbench.Accent,
                modifier = Modifier.padding(top = 7.dp)
            )
            if (annotationTool != AnnotationTool.OFF && (imageWidth <= 0 || imageHeight <= 0)) {
                Text(
                    "The preview is still loading; annotations can be placed when it appears.",
                    fontSize = 9.sp,
                    lineHeight = 13.sp,
                    color = Workbench.Warning,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            if (annotations.isEmpty()) {
                Text(
                    "No annotations yet. Arrows, boxes, labels and measurements are available above.",
                    fontSize = 9.sp,
                    lineHeight = 13.sp,
                    color = Workbench.Faint,
                    modifier = Modifier.padding(vertical = 9.dp)
                )
            } else {
                Spacer(Modifier.height(6.dp))
                annotations.asReversed().forEach { annotation ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                annotation.kind.label.uppercase() +
                                    (annotation.frameMs?.let { " · ${timecode(it)}" } ?: ""),
                                fontSize = 8.5.sp,
                                letterSpacing = 0.6.sp,
                                fontWeight = FontWeight.Medium,
                                color = Workbench.Accent
                            )
                            Text(
                                annotation.summary(imageWidth, imageHeight),
                                fontSize = 9.sp,
                                lineHeight = 12.sp,
                                color = Workbench.Muted
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        SmallAction(
                            "DELETE",
                            { onDeleteAnnotation(annotation.id) },
                            tone = Workbench.Danger
                        )
                    }
                    Hairline(Workbench.Border.copy(alpha = 0.4f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    horizontalArrangement = Arrangement.End
                ) {
                    SmallAction("CLEAR ALL", onClearAnnotations, tone = Workbench.Danger)
                }
            }

            Text(
                "Marks for the current video frame are shown in Single view. The report draws the " +
                    "marks for the examined frame and lists every mark with its frame time.",
                fontSize = 8.5.sp,
                lineHeight = 12.sp,
                color = Workbench.Faint,
                modifier = Modifier.padding(top = 10.dp, bottom = 12.dp)
            )
        }
    }
}

@Composable
private fun CompareChip(
    mode: CompareMode,
    selected: CompareMode,
    onSelect: (CompareMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val active = mode == selected
    androidx.compose.foundation.layout.Box(
        modifier = modifier
            .height(30.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(if (active) Workbench.AccentDeep else Workbench.PanelRaised)
            .border(
                1.dp,
                if (active) Workbench.Accent else Workbench.Border,
                RoundedCornerShape(2.dp)
            )
            .clickable { onSelect(mode) }
            .padding(horizontal = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            mode.label.uppercase(),
            fontSize = 8.sp,
            lineHeight = 10.sp,
            letterSpacing = 0.3.sp,
            color = if (active) Workbench.Accent else Workbench.Muted,
            maxLines = 1,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
    }
}

@Composable
private fun ToolChip(
    tool: AnnotationTool,
    selected: AnnotationTool,
    onSelect: (AnnotationTool) -> Unit
) {
    val active = tool == selected
    androidx.compose.foundation.layout.Box(
        modifier = Modifier
            .height(30.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(if (active) Workbench.AccentDeep else Workbench.PanelRaised)
            .border(
                1.dp,
                if (active) Workbench.Accent else Workbench.Border,
                RoundedCornerShape(2.dp)
            )
            .clickable { onSelect(tool) }
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            tool.label.uppercase(),
            fontSize = 8.5.sp,
            letterSpacing = 0.4.sp,
            color = if (active) Workbench.Accent else Workbench.Muted
        )
    }
}
