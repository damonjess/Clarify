package com.clarify.evidence.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.clarify.evidence.data.EvidenceItem
import com.clarify.evidence.data.EvidenceStore
import com.clarify.evidence.media.Adjustments
import com.clarify.evidence.media.Imaging
import com.clarify.evidence.media.VideoFrames
import com.clarify.evidence.report.Report
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToLong

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    initial: EvidenceItem,
    store: EvidenceStore,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var item by remember { mutableStateOf(initial) }
    var adjustments by remember { mutableStateOf(Adjustments()) }
    var bitmap by remember { mutableStateOf<Bitmap?>(null) }
    var scrub by remember { mutableStateOf(0f) }
    var frameMs by remember { mutableStateOf(0L) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    val sourceFile = remember(item.id) { store.originalFile(item) }
    val durationMs = (item.durationMs ?: 0L).coerceAtLeast(1L)

    LaunchedEffect(item.id, frameMs) {
        val file = sourceFile ?: return@LaunchedEffect
        busy = true
        bitmap = withContext(Dispatchers.IO) {
            if (item.kind == "video") VideoFrames.frameAt(file, frameMs) else Imaging.decode(file)
        }
        busy = false
    }

    val previewFilter = remember(adjustments) {
        val values = Imaging.colorMatrix(adjustments).array
        ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix(values))
    }

    fun exportStill() {
        scope.launch {
            busy = true
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val source = if (item.kind == "video") {
                        bitmap
                    } else {
                        sourceFile?.let { Imaging.decode(it, maxDimension = 6000) }
                    } ?: error("Nothing loaded to export")
                    val rendered = Imaging.apply(source, adjustments)
                    store.exportDerivative(
                        item = item,
                        bitmap = rendered,
                        tool = if (item.kind == "video") "Frame export" else "Adjustment export",
                        detail = adjustments.describe() +
                            if (item.kind == "video") " · frame at ${frameMs / 1000.0}s" else ""
                    )
                }
            }
            busy = false
            outcome.onSuccess {
                item = it
                message = "Saved a new PNG next to the original and logged the step."
            }.onFailure {
                message = "Export failed: ${it.message}"
            }
        }
    }

    fun verifyHash() {
        scope.launch {
            busy = true
            val (intact, hash) = withContext(Dispatchers.IO) { store.verify(item) }
            val logged = withContext(Dispatchers.IO) {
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
            item = logged
            busy = false
            message = if (intact) {
                "Verified: the stored original is byte-for-byte unchanged."
            } else {
                "Mismatch: the stored original has changed since import."
            }
        }
    }

    fun writeReport() {
        scope.launch {
            busy = true
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val (intact, _) = store.verify(item)
                    Report.write(context, item, intact)
                }
            }
            busy = false
            outcome.onSuccess { file ->
                message = "Report written: ${file.name}"
                runCatching { shareFile(context, file, "application/pdf") }
            }.onFailure {
                message = "Report failed: ${it.message}"
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(item.name, fontFamily = FontFamily.Monospace, maxLines = 1) },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 200.dp, max = 400.dp)
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                val current = bitmap
                if (current != null) {
                    Image(
                        bitmap = current.asImageBitmap(),
                        contentDescription = "Exhibit preview",
                        modifier = Modifier.fillMaxWidth(),
                        contentScale = ContentScale.Fit,
                        colorFilter = previewFilter
                    )
                } else {
                    Text(
                        if (busy) "Loading…" else "Preview not available",
                        color = Color(0xFFB9C2C9)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            if (item.kind == "video") {
                Text(
                    "Frame at ${"%.2f".format(scrub / 1000f)}s of ${EvidenceStore.formatDuration(durationMs)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = scrub,
                    onValueChange = { scrub = it },
                    onValueChangeFinished = { frameMs = scrub.roundToLong() },
                    valueRange = 0f..durationMs.toFloat()
                )
            }

            SliderRow(
                label = "Brightness ${"%.2f".format(adjustments.brightness)}",
                value = adjustments.brightness,
                range = -1f..1f,
                onChange = { adjustments = adjustments.copy(brightness = it) }
            )
            SliderRow(
                label = "Contrast ${"%.2f".format(adjustments.contrast)}",
                value = adjustments.contrast,
                range = 0.2f..2f,
                onChange = { adjustments = adjustments.copy(contrast = it) }
            )
            SliderRow(
                label = "Saturation ${"%.2f".format(adjustments.saturation)}",
                value = adjustments.saturation,
                range = 0f..2f,
                onChange = { adjustments = adjustments.copy(saturation = it) }
            )

            SwitchRow(
                label = "Grayscale",
                checked = adjustments.grayscale,
                onChange = { adjustments = adjustments.copy(grayscale = it) }
            )
            SwitchRow(
                label = "Invert",
                checked = adjustments.invert,
                onChange = { adjustments = adjustments.copy(invert = it) }
            )

            Spacer(Modifier.height(8.dp))

            Button(
                onClick = { exportStill() },
                enabled = !busy && bitmap != null,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (item.kind == "video") "Save this frame as PNG" else "Save adjusted copy as PNG")
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { verifyHash() },
                    enabled = !busy,
                    modifier = Modifier.weight(1f)
                ) { Text("Verify hash") }
                OutlinedButton(
                    onClick = { writeReport() },
                    enabled = !busy,
                    modifier = Modifier.weight(1f)
                ) { Text("PDF report") }
            }

            if (busy) {
                Spacer(Modifier.height(8.dp))
                CircularProgressIndicator(modifier = Modifier.height(18.dp))
            }

            message?.let {
                Spacer(Modifier.height(8.dp))
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Spacer(Modifier.height(16.dp))
            Text("Exhibit details", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            item.details.forEach { (key, value) ->
                Text(
                    "$key: $value",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 1.dp)
                )
            }

            Spacer(Modifier.height(16.dp))
            Text("Processing log", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(6.dp))
            item.operations.reversed().forEach { operation ->
                Text(
                    "${EvidenceStore.formatTimestamp(operation.at)} · ${operation.tool}",
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace
                )
                Text(
                    operation.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                operation.output?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(6.dp))
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Text(label, style = MaterialTheme.typography.bodySmall)
    Slider(value = value, onValueChange = onChange, valueRange = range)
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** Hands a generated file to another app (mail, messaging, cloud drive) without exposing it publicly. */
private fun shareFile(context: Context, file: java.io.File, mime: String) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mime
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, "Share report"))
}
