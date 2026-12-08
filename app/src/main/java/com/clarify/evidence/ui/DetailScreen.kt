package com.clarify.evidence.ui

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.clarify.evidence.data.EvidenceItem
import com.clarify.evidence.data.EvidenceStore
import com.clarify.evidence.media.Annotation
import com.clarify.evidence.media.AnnotationKind
import com.clarify.evidence.media.CompareEngine
import com.clarify.evidence.media.FilterEngine
import com.clarify.evidence.media.FilterInstance
import com.clarify.evidence.media.FilterType
import com.clarify.evidence.media.Imaging
import com.clarify.evidence.media.VideoFrames
import com.clarify.evidence.report.Report
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import kotlin.math.roundToInt

private enum class WorkspaceTab(val label: String) {
    FILTERS("Filters"),
    SETTINGS("Settings"),
    HISTORY("History"),
    EXAMINE("Examine"),
    INFO("Info")
}

/**
 * The examination workspace, modelled on the way desktop forensic suites work: one chain of
 * filters over an untouched source, a library to add from, a settings page per filter, a history
 * strip with per-step bypass, and a viewer that can show the input for comparison.
 */
@Composable
fun DetailScreen(
    initial: EvidenceItem,
    store: EvidenceStore,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val scope = rememberCoroutineScope()

    var item by remember(initial.id) { mutableStateOf(initial) }
    val sourceFile = remember(initial.id) { store.originalFile(initial) }

    var chain by remember(initial.id) { mutableStateOf<List<FilterInstance>>(emptyList()) }
    var chainLoaded by remember(initial.id) { mutableStateOf(false) }
    var selectedId by remember(initial.id) { mutableStateOf<String?>(null) }
    var tab by remember(initial.id) { mutableStateOf(WorkspaceTab.FILTERS) }
    var base by remember(initial.id) { mutableStateOf<Bitmap?>(null) }
    var processed by remember(initial.id) { mutableStateOf<Bitmap?>(null) }
    var loadingBase by remember(initial.id) { mutableStateOf(true) }
    var rendering by remember(initial.id) { mutableStateOf(false) }
    var bypass by remember(initial.id) { mutableStateOf(false) }
    var frameMs by remember(initial.id) { mutableLongStateOf(0L) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var integrity by remember { mutableStateOf<Boolean?>(null) }
    var lastExport by remember { mutableStateOf<File?>(null) }
    val undo = remember { mutableStateListOf<UndoStep>() }
    var lastTunedId by remember { mutableStateOf<String?>(null) }
    var lastTuneAt by remember { mutableLongStateOf(0L) }

    // Examine mode: comparison is a view state, annotations are overlays stored beside the chain.
    var annotations by remember(initial.id) { mutableStateOf<List<Annotation>>(emptyList()) }
    var annotationsLoaded by remember(initial.id) { mutableStateOf(false) }
    var annotationTool by remember(initial.id) { mutableStateOf(AnnotationTool.OFF) }
    var compareMode by remember(initial.id) { mutableStateOf(CompareMode.SINGLE) }
    var blinkMs by remember(initial.id) { mutableFloatStateOf(700f) }
    var wipe by remember(initial.id) { mutableFloatStateOf(0.5f) }
    var overlay by remember(initial.id) { mutableFloatStateOf(0.5f) }
    var diffGain by remember(initial.id) { mutableFloatStateOf(4f) }
    var difference by remember(initial.id) { mutableStateOf<Bitmap?>(null) }
    var differenceNote by remember(initial.id) { mutableStateOf<String?>(null) }
    var pendingTextPoint by remember(initial.id) { mutableStateOf<Offset?>(null) }
    var textDraft by remember { mutableStateOf("") }
    var confirmClearAnnotations by remember { mutableStateOf(false) }

    val isVideo = item.kind == "video"
    val durationMs = (item.durationMs ?: 0L).coerceAtLeast(1L)
    val selected = chain.firstOrNull { it.id == selectedId }
    val selectedPosition = chain.indexOfFirst { it.id == selectedId }
    val outputs by produceState<List<File>>(emptyList(), item.id, item.operations.size) {
        value = withContext(Dispatchers.IO) { store.derivatives(item) }
    }
    val reports by produceState<List<File>>(emptyList(), item.id, item.operations.size) {
        value = withContext(Dispatchers.IO) { store.reports(item) }
    }

    fun handleBack() {
        if (chainLoaded) runCatching { store.saveChain(item, chain) }
        if (annotationsLoaded) runCatching { store.saveAnnotations(item, annotations) }
        onBack()
    }

    fun pushUndo(label: String) {
        undo.add(UndoStep(chain, label))
        while (undo.size > 20) undo.removeAt(0)
    }

    fun commit(next: List<FilterInstance>, label: String) {
        pushUndo(label)
        chain = next
        lastTunedId = null
        if (selectedId != null && next.none { it.id == selectedId }) {
            selectedId = next.lastOrNull()?.id
        }
    }

    fun undoLast() {
        if (undo.isEmpty()) return
        val previous = undo.removeAt(undo.lastIndex)
        chain = previous.chain
        selectedId = chain.lastOrNull()?.id
        lastTunedId = null
    }

    fun addFilter(type: FilterType) {
        val instance = FilterInstance.create(type)
        commit(chain + instance, "add")
        selectedId = instance.id
        tab = WorkspaceTab.SETTINGS
    }

    /**
     * Slider drags are coalesced into one undo step: the first change after switching filter or
     * pausing pushes the pre-tune chain, and the rest of the drag updates in place. Discrete
     * choices are a single committed step and must never be merged with a neighbouring drag.
     */
    fun updateFilter(updated: FilterInstance, coalesce: Boolean) {
        if (!coalesce) {
            commit(chain.map { if (it.id == updated.id) updated else it }, "setting")
            return
        }
        val now = System.currentTimeMillis()
        if (lastTunedId != updated.id || now - lastTuneAt > 900L) {
            pushUndo("tune")
        }
        lastTunedId = updated.id
        lastTuneAt = now
        chain = chain.map { if (it.id == updated.id) updated else it }
    }

    fun toggleFilter(id: String, enabled: Boolean) {
        commit(
            chain.map { if (it.id == id) it.copy(enabled = enabled) else it },
            if (enabled) "enable" else "bypass"
        )
    }

    fun moveFilter(id: String, delta: Int) {
        val index = chain.indexOfFirst { it.id == id }
        val target = index + delta
        if (index < 0 || target !in chain.indices) return
        val mutable = chain.toMutableList()
        mutable.add(target, mutable.removeAt(index))
        commit(mutable, "move")
    }

    fun duplicateFilter(id: String) {
        val index = chain.indexOfFirst { it.id == id }
        if (index < 0) return
        val copy = chain[index].copy(id = UUID.randomUUID().toString())
        val mutable = chain.toMutableList()
        mutable.add(index + 1, copy)
        commit(mutable, "duplicate")
        selectedId = copy.id
    }

    fun deleteFilter(id: String) {
        if (chain.none { it.id == id }) return
        commit(chain.filterNot { it.id == id }, "delete")
    }

    fun clearChain() {
        if (chain.isEmpty()) return
        commit(emptyList(), "clear")
        selectedId = null
    }

    fun addAnnotation(kind: AnnotationKind, start: Offset, end: Offset) {
        if (kind != AnnotationKind.TEXT && (end - start).getDistance() < 0.004f) return
        annotations = annotations + Annotation(
            id = UUID.randomUUID().toString(),
            kind = kind,
            startX = start.x.coerceIn(0f, 1f),
            startY = start.y.coerceIn(0f, 1f),
            endX = end.x.coerceIn(0f, 1f),
            endY = end.y.coerceIn(0f, 1f),
            frameMs = if (isVideo) frameMs else null
        )
    }

    fun addTextAnnotation(point: Offset, text: String) {
        val label = text.trim()
        if (label.isEmpty()) return
        annotations = annotations + Annotation(
            id = UUID.randomUUID().toString(),
            kind = AnnotationKind.TEXT,
            startX = point.x.coerceIn(0f, 1f),
            startY = point.y.coerceIn(0f, 1f),
            endX = point.x.coerceIn(0f, 1f),
            endY = point.y.coerceIn(0f, 1f),
            text = label,
            frameMs = if (isVideo) frameMs else null
        )
    }

    fun deleteAnnotation(id: String) {
        annotations = annotations.filterNot { it.id == id }
    }

    fun clearAnnotations() {
        annotations = emptyList()
    }

    fun exportRender() {
        if (busy) return
        // Everything used by the render and by the log is snapshotted before the first coroutine
        // starts, so an edit or a scrub during export cannot make the record disagree with the file.
        val chainSnapshot = chain
        val frameSnapshot = frameMs
        val itemSnapshot = item
        val version = EvidenceStore.appVersion(context)
        scope.launch {
            busy = true
            status = "Rendering the chain at export resolution…"
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    store.saveChain(itemSnapshot, chainSnapshot)
                    val file = sourceFile ?: error("the stored original is missing")
                    val source = if (isVideo) {
                        VideoFrames.frameAt(file, frameSnapshot, Imaging.EXPORT_MAX_DIMENSION)
                    } else {
                        Imaging.decode(
                            file,
                            Imaging.EXPORT_MAX_DIMENSION,
                            samplingCeiling = Imaging.EXPORT_MAX_DIMENSION
                        )
                    } ?: error("the source could not be decoded")
                    val rendered = FilterEngine.render(source, chainSnapshot)
                    val description = buildString {
                        append("Chain 1 · ")
                        val active = chainSnapshot.filter { it.enabled }
                        if (active.isEmpty()) {
                            append("no enabled filters")
                        } else {
                            append(active.joinToString(" -> ") { it.describe() })
                        }
                        if (isVideo) append(" · frame at ${timecode(frameSnapshot)}")
                        append(" · rendered ${rendered.width} × ${rendered.height} px")
                        append(" · Clarify $version")
                    }
                    val result = store.exportDerivative(
                        item = itemSnapshot,
                        bitmap = rendered,
                        tool = if (isVideo) "Frame export" else "Chain export",
                        detail = description
                    )
                    result to "${rendered.width} × ${rendered.height}"
                }
            }
            busy = false
            outcome.onSuccess { (result, dimensions) ->
                item = result.item
                lastExport = result.file
                status = "Exported ${result.file.name} ($dimensions) · ready to share"
            }.onFailure {
                status = "Export failed: ${it.message}"
            }
        }
    }

    fun verifyOriginal() {
        if (busy) return
        scope.launch {
            busy = true
            val (intact, hash) = withContext(Dispatchers.IO) { store.verify(item) }
            integrity = intact
            val updated = withContext(Dispatchers.IO) {
                store.addOperation(
                    item = item,
                    tool = "Verify",
                    detail = if (intact) {
                        "Stored original matches the hash recorded at import"
                    } else {
                        "HASH MISMATCH - stored original no longer matches the hash recorded at import"
                    },
                    output = hash
                )
            }
            item = updated
            busy = false
            status = if (intact) {
                "Verified: the stored original is byte-for-byte unchanged."
            } else {
                "Mismatch: the stored original has changed since import."
            }
        }
    }

    fun writeReport() {
        if (busy) return
        // The report claims to contain the saved chain, so snapshot the chain and flush it before
        // rendering the PDF and log entry.
        val chainSnapshot = chain
        val itemSnapshot = item
        val frameSnapshot = frameMs
        val annotationsSnapshot = annotations
        scope.launch {
            busy = true
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    store.saveChain(itemSnapshot, chainSnapshot)
                    val (intact, _) = store.verify(itemSnapshot)
                    // Decode the exact source frame at report time instead of borrowing the
                    // viewer's bitmap: pressing Report straight after a scrub must not embed the
                    // previous frame. Then render the chain for the comparison page.
                    val sourceFileSnapshot = sourceFile ?: error("the stored original is missing")
                    val sourcePreview = if (isVideo) {
                        VideoFrames.frameAt(
                            sourceFileSnapshot,
                            frameSnapshot,
                            Imaging.PREVIEW_MAX_DIMENSION
                        )
                    } else {
                        Imaging.decode(sourceFileSnapshot, Imaging.PREVIEW_MAX_DIMENSION)
                    }
                    val outputPreview = sourcePreview?.let {
                        runCatching { FilterEngine.render(it, chainSnapshot) }.getOrNull()
                    }
                    val report = Report.write(
                        context = context,
                        item = itemSnapshot,
                        originalIntact = intact,
                        chain = chainSnapshot,
                        sourcePreview = sourcePreview,
                        outputPreview = outputPreview,
                        frameMs = if (isVideo) frameSnapshot else null,
                        annotations = annotationsSnapshot
                    )
                    val updated = store.addOperation(
                        item = itemSnapshot,
                        tool = "Report",
                        detail = buildString {
                            append("PDF report with the saved filter chain ")
                            append("(${chainSnapshot.count { it.enabled }} enabled of ${chainSnapshot.size}) ")
                            append("and integrity check")
                            if (isVideo) append(" · frame at ${timecode(frameSnapshot)}")
                            if (annotationsSnapshot.isNotEmpty()) {
                                append(" · ${annotationsSnapshot.size} annotations")
                            }
                        },
                        output = "${report.file.name} · SHA-256 ${report.sha256}"
                    )
                    Triple(report.file, intact, updated)
                }
            }
            busy = false
            outcome.onSuccess { (file, intact, updated) ->
                item = updated
                integrity = intact
                status = "Report written: ${file.name}"
                runCatching { shareFile(context, file, "application/pdf") }
            }.onFailure {
                status = "Report failed: ${it.message}"
            }
        }
    }

    BackHandler { handleBack() }

    LaunchedEffect(initial.id) {
        val saved = withContext(Dispatchers.IO) { store.loadChain(initial) }
        chain = saved
        selectedId = saved.lastOrNull()?.id
        tab = if (saved.isEmpty()) WorkspaceTab.FILTERS else WorkspaceTab.SETTINGS
        chainLoaded = true
        val savedAnnotations = withContext(Dispatchers.IO) { store.loadAnnotations(initial) }
        annotations = savedAnnotations
        annotationsLoaded = true
    }

    LaunchedEffect(initial.id, frameMs) {
        loadingBase = true
        val file = sourceFile
        base = withContext(Dispatchers.IO) {
            when {
                file == null -> null
                isVideo -> VideoFrames.frameAt(file, frameMs, Imaging.PREVIEW_MAX_DIMENSION)
                else -> Imaging.decode(file, Imaging.PREVIEW_MAX_DIMENSION)
            }
        }
        loadingBase = false
    }

    LaunchedEffect(base, chain) {
        val source = base
        if (source == null) {
            processed = null
            return@LaunchedEffect
        }
        if (chain.none { it.enabled }) {
            processed = source
            return@LaunchedEffect
        }
        rendering = true
        try {
            delay(80)
            val outcome = withContext(Dispatchers.Default) {
                runCatching { FilterEngine.render(source, chain) }
            }
            outcome.onSuccess { processed = it }
            outcome.onFailure {
                processed = source
                status = "Preview failed: ${it.message}"
            }
        } finally {
            rendering = false
        }
    }

    LaunchedEffect(compareMode, base, processed, diffGain) {
        if (compareMode != CompareMode.DIFFERENCE) {
            difference = null
            differenceNote = null
            return@LaunchedEffect
        }
        val input = base
        val output = processed
        if (input == null || output == null) {
            difference = null
            differenceNote = "Waiting for the source and chain output."
            return@LaunchedEffect
        }
        if (input.width != output.width || input.height != output.height) {
            difference = null
            differenceNote = "Difference needs matching dimensions; Rotate/Flip changes them."
            return@LaunchedEffect
        }
        delay(80)
        val result = withContext(Dispatchers.Default) {
            runCatching { CompareEngine.difference(input, output, diffGain) }.getOrNull()
        }
        difference = result
        differenceNote = if (result == null) "Difference could not be rendered." else null
    }

    LaunchedEffect(chain, chainLoaded) {
        if (!chainLoaded) return@LaunchedEffect
        delay(250)
        val outcome = withContext(Dispatchers.IO) {
            runCatching { store.saveChain(item, chain) }
        }
        outcome.onFailure { status = "Chain not saved: ${it.message}" }
    }

    LaunchedEffect(annotations, annotationsLoaded) {
        if (!annotationsLoaded) return@LaunchedEffect
        delay(250)
        withContext(Dispatchers.IO) {
            runCatching { store.saveAnnotations(item, annotations) }
        }.onFailure { status = "Annotations not saved: ${it.message}" }
    }

    val latestChain by rememberUpdatedState(chain)
    val latestLoaded by rememberUpdatedState(chainLoaded)
    val latestAnnotations by rememberUpdatedState(annotations)
    val latestAnnotationsLoaded by rememberUpdatedState(annotationsLoaded)
    DisposableEffect(initial.id) {
        onDispose {
            if (latestLoaded) runCatching { store.saveChain(item, latestChain) }
            if (latestAnnotationsLoaded) {
                runCatching { store.saveAnnotations(item, latestAnnotations) }
            }
        }
    }

    val tabBar: @Composable () -> Unit = {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .background(Workbench.Chrome)
        ) {
            WorkspaceTab.values().forEach { entry ->
                val active = tab == entry
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable { tab = entry }
                        .padding(top = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            entry.label.uppercase(),
                            fontSize = 8.5.sp,
                            letterSpacing = 0.5.sp,
                            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                            color = if (active) Workbench.Text else Workbench.Muted,
                            maxLines = 1
                        )
                        if (entry == WorkspaceTab.HISTORY && chain.isNotEmpty()) {
                            Spacer(Modifier.width(4.dp))
                            Text(
                                "${chain.size}",
                                fontSize = 8.sp,
                                fontFamily = Workbench.Monospace,
                                color = Workbench.Accent
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .background(if (active) Workbench.Accent else Color.Transparent)
                    )
                }
            }
        }
    }

    val tabPanel: @Composable () -> Unit = {
        when (tab) {
            WorkspaceTab.FILTERS -> FilterLibraryPanel(
                chain = chain,
                onAdd = ::addFilter,
                modifier = Modifier.fillMaxSize()
            )

            WorkspaceTab.SETTINGS -> FilterSettingsPanel(
                filter = selected,
                position = selectedPosition.coerceAtLeast(0),
                chainSize = chain.size,
                onChange = { updateFilter(it, coalesce = true) },
                onSetting = { updateFilter(it, coalesce = false) },
                onToggleEnabled = { enabled -> selected?.let { toggleFilter(it.id, enabled) } },
                onDelete = { selected?.let { deleteFilter(it.id) } },
                onMove = { delta -> selected?.let { moveFilter(it.id, delta) } },
                onDuplicate = { selected?.let { duplicateFilter(it.id) } },
                onOpenLibrary = { tab = WorkspaceTab.FILTERS },
                modifier = Modifier.fillMaxSize()
            )

            WorkspaceTab.HISTORY -> HistoryPanel(
                chain = chain,
                selectedId = selectedId,
                canUndo = undo.isNotEmpty(),
                undoLabel = undo.lastOrNull()?.label,
                onSelect = { id ->
                    selectedId = id
                    tab = WorkspaceTab.SETTINGS
                },
                onToggle = ::toggleFilter,
                onMove = ::moveFilter,
                onDuplicate = ::duplicateFilter,
                onDelete = ::deleteFilter,
                onClear = ::clearChain,
                onUndo = ::undoLast,
                onOpenLibrary = { tab = WorkspaceTab.FILTERS },
                modifier = Modifier.fillMaxSize()
            )

            WorkspaceTab.EXAMINE -> ExaminePanel(
                compareMode = compareMode,
                onCompareMode = {
                    compareMode = it
                    if (it != CompareMode.SINGLE) annotationTool = AnnotationTool.OFF
                },
                blinkMs = blinkMs,
                onBlinkMs = { blinkMs = it },
                wipe = wipe,
                onWipe = { wipe = it },
                overlay = overlay,
                onOverlay = { overlay = it },
                diffGain = diffGain,
                onDiffGain = { diffGain = it },
                differenceNote = differenceNote,
                annotations = annotations,
                annotationTool = annotationTool,
                onAnnotationTool = {
                    annotationTool = it
                    if (it != AnnotationTool.OFF) {
                        compareMode = CompareMode.SINGLE
                        bypass = false
                    }
                },
                imageWidth = processed?.width ?: base?.width ?: 0,
                imageHeight = processed?.height ?: base?.height ?: 0,
                onDeleteAnnotation = ::deleteAnnotation,
                onClearAnnotations = { confirmClearAnnotations = true },
                modifier = Modifier.fillMaxSize()
            )

            WorkspaceTab.INFO -> InfoPanel(
                item = item,
                chain = chain,
                annotationCount = annotations.size,
                integrity = integrity,
                preview = if (bypass) base else (processed ?: base),
                outputs = outputs,
                reports = reports,
                onVerify = ::verifyOriginal,
                onReport = ::writeReport,
                onShareOutput = { output -> shareFile(context, output, "image/png") },
                onShareReport = { report -> shareFile(context, report, "application/pdf") },
                modifier = Modifier.fillMaxSize()
            )
        }
    }

    val chainStrip: @Composable () -> Unit = {
        ChainStrip(
            chain = chain,
            selectedId = selectedId,
            isVideo = isVideo,
            sourceName = sourceFile?.name ?: "original",
            onSelect = { id ->
                selectedId = id
                tab = WorkspaceTab.SETTINGS
            },
            onToggle = ::toggleFilter,
            onAdd = { tab = WorkspaceTab.FILTERS }
        )
    }

    val viewer: @Composable (Modifier) -> Unit = { modifier ->
        ViewerPane(
            source = base,
            output = processed ?: base,
            exhibitName = item.name,
            showInput = bypass,
            compareMode = compareMode,
            difference = difference,
            differenceNote = differenceNote,
            blinkMs = blinkMs.roundToInt(),
            wipe = wipe,
            overlay = overlay,
            annotations = annotations.filter { !isVideo || it.isOnFrame(frameMs, item.frameRate) },
            annotationTool = annotationTool,
            loading = loadingBase,
            rendering = rendering,
            frameMs = if (isVideo) frameMs else null,
            onAddAnnotation = { kind, start, end -> addAnnotation(kind, start, end) },
            onRequestText = { point ->
                pendingTextPoint = point
                textDraft = ""
            },
            modifier = modifier
        )
    }

    val timeline: @Composable () -> Unit = {
        if (isVideo) {
            VideoTimeline(
                durationMs = durationMs,
                frameMs = frameMs,
                frameRate = item.frameRate,
                onSeek = { frameMs = it.coerceIn(0L, durationMs) }
            )
        }
    }

    if (confirmClearAnnotations) {
        AlertDialog(
            onDismissRequest = { confirmClearAnnotations = false },
            containerColor = Workbench.PanelRaised,
            title = { Text("Clear annotations?", fontSize = 15.sp, color = Workbench.Text) },
            text = {
                Text(
                    "This removes all ${annotations.size} overlay annotations from this exhibit. " +
                        "The evidence pixels, filter chain and exported files are unchanged.",
                    fontSize = 12.sp,
                    color = Workbench.Muted
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        clearAnnotations()
                        confirmClearAnnotations = false
                    }
                ) { Text("CLEAR ALL") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearAnnotations = false }) { Text("CANCEL") }
            }
        )
    }

    val textPoint = pendingTextPoint
    if (textPoint != null) {
        AlertDialog(
            onDismissRequest = { pendingTextPoint = null },
            containerColor = Workbench.PanelRaised,
            title = { Text("Add label", fontSize = 15.sp, color = Workbench.Text) },
            text = {
                OutlinedTextField(
                    value = textDraft,
                    onValueChange = { textDraft = it.take(60) },
                    singleLine = false,
                    maxLines = 3,
                    label = { Text("Label", fontSize = 12.sp) },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        addTextAnnotation(textPoint, textDraft)
                        pendingTextPoint = null
                    },
                    enabled = textDraft.isNotBlank()
                ) { Text("ADD LABEL") }
            },
            dismissButton = {
                TextButton(onClick = { pendingTextPoint = null }) { Text("CANCEL") }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Workbench.Window)
            .windowInsetsPadding(WindowInsets.safeDrawing)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .background(Workbench.Chrome)
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .clickable(onClick = ::handleBack),
                contentAlignment = Alignment.Center
            ) {
                WbIcon(WbGlyph.BACK, size = 17.dp, tint = Workbench.Text)
            }
            Spacer(Modifier.width(4.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    item.name,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Workbench.Text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    buildString {
                        append(item.kind.uppercase())
                        item.width?.let { width -> append(" · ${width} × ${item.height ?: "?"}") }
                        if (isVideo) append(" · ${timecode(frameMs)}")
                        append(" · SHA ${item.sha256.take(10)}…")
                    },
                    fontSize = 7.5.sp,
                    fontFamily = FontFamily.Monospace,
                    color = Workbench.Faint,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(6.dp))
            WbTag(
                text = when (integrity) {
                    true -> "VERIFIED"
                    false -> "MISMATCH"
                    null -> "UNVERIFIED"
                },
                tint = when (integrity) {
                    true -> Workbench.Good
                    false -> Workbench.Danger
                    null -> Workbench.Muted
                }
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .background(Workbench.Ribbon)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ToolButton(
                glyph = WbGlyph.EYE,
                label = "Show Input",
                active = bypass,
                onClick = {
                    bypass = !bypass
                    if (bypass) annotationTool = AnnotationTool.OFF
                }
            )
            ToolButton(
                glyph = WbGlyph.SPLIT,
                label = "Compare",
                active = compareMode != CompareMode.SINGLE,
                onClick = {
                    // A quick way into comparison without leaving the viewer.
                    annotationTool = AnnotationTool.OFF
                    compareMode = when (compareMode) {
                        CompareMode.SINGLE -> CompareMode.SIDE
                        CompareMode.SIDE -> CompareMode.BLINK
                        CompareMode.BLINK -> CompareMode.DIFFERENCE
                        CompareMode.DIFFERENCE -> CompareMode.WIPE
                        CompareMode.WIPE -> CompareMode.OVERLAY
                        CompareMode.OVERLAY -> CompareMode.SINGLE
                    }
                    tab = if (compareMode == CompareMode.SINGLE) tab else WorkspaceTab.EXAMINE
                }
            )
            ToolButton(
                glyph = WbGlyph.ANNOTATE,
                label = "Annotate",
                active = annotationTool != AnnotationTool.OFF,
                onClick = {
                    annotationTool = if (annotationTool == AnnotationTool.OFF) {
                        AnnotationTool.ARROW
                    } else {
                        AnnotationTool.OFF
                    }
                    if (annotationTool != AnnotationTool.OFF) {
                        compareMode = CompareMode.SINGLE
                        bypass = false
                        tab = WorkspaceTab.EXAMINE
                    }
                }
            )
            RibbonDivider()
            ToolButton(
                glyph = WbGlyph.EXPORT,
                label = "Export",
                onClick = ::exportRender,
                enabled = !busy && sourceFile != null
            )
            ToolButton(
                glyph = WbGlyph.SHARE,
                label = "Share",
                onClick = { lastExport?.let { shareFile(context, it, "image/png") } },
                enabled = !busy && lastExport != null
            )
            ToolButton(
                glyph = WbGlyph.VERIFY,
                label = "Verify",
                onClick = ::verifyOriginal,
                enabled = !busy
            )
            ToolButton(
                glyph = WbGlyph.REPORT,
                label = "Report",
                onClick = ::writeReport,
                enabled = !busy
            )
            RibbonDivider()
            ToolButton(
                glyph = WbGlyph.UNDO,
                label = "Undo",
                onClick = ::undoLast,
                enabled = undo.isNotEmpty()
            )
            ToolButton(
                glyph = WbGlyph.RESET,
                label = "Clear Chain",
                onClick = ::clearChain,
                enabled = chain.isNotEmpty()
            )
            Spacer(Modifier.width(4.dp))
        }

        if (busy) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(2.dp),
                color = Workbench.Accent,
                trackColor = Workbench.Ribbon
            )
        }

        Box(Modifier.fillMaxWidth().weight(1f)) {
            // Orientation, not the current window height, decides the layout: a keyboard or an
            // IME resize must not flip a phone into the landscape two-pane arrangement mid-edit.
            if (landscape) {
                // Tablet / landscape: the chain lives in the History tab so the viewer keeps the
                // full height, which is how a desktop suite arranges its panes.
                Row(Modifier.fillMaxSize()) {
                    viewer(Modifier.weight(1.45f).fillMaxHeight())
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        tabBar()
                        Box(Modifier.fillMaxWidth().weight(1f)) { tabPanel() }
                        timeline()
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    viewer(Modifier.fillMaxWidth().weight(1f))
                    chainStrip()
                    tabBar()
                    Box(Modifier.fillMaxWidth().weight(1.05f)) { tabPanel() }
                    timeline()
                }
            }
        }

        val statusText = status ?: when {
            busy -> "WORKING…"
            rendering -> "RENDERING CHAIN…"
            loadingBase -> "DECODING SOURCE…"
            else -> "CHAIN 1 — ${chain.count { it.enabled }} OF ${chain.size} FILTERS ACTIVE"
        }
        val tone = when {
            status == null -> Workbench.Muted
            status!!.contains("fail", true) ||
                status!!.contains("mismatch", true) ||
                status!!.contains("could not", true) -> Workbench.Danger
            status!!.startsWith("Verified") ||
                status!!.startsWith("Exported") ||
                status!!.startsWith("Report") -> Workbench.Good
            else -> Workbench.Accent
        }
        StatusStrip(
            left = statusText,
            right = "${item.width ?: "?"}×${item.height ?: "?"} · ${item.kind.uppercase()}",
            tone = tone
        )
    }
}

private data class UndoStep(val chain: List<FilterInstance>, val label: String)

/** Hands a generated file to another app without exposing it publicly. */
private fun shareFile(context: Context, file: File, mime: String) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Share file"))
}
